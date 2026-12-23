package com.magiii.televipnext.core.classes;

import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Epoch-synced O(1) TL runtime class classifier replacing long linear {@code ClassLoad.isTlInstance}
 * chains on hot RPC and update paths.
 */
public final class TlClassDispatch<T> {

    private static final Object NONE_SENTINEL = new Object();

    private static final class Rule<T> {
        final String className;
        final String fallbackSimpleName;
        final T value;

        Rule(String className, String fallbackSimpleName, T value) {
            this.className = className;
            this.fallbackSimpleName = fallbackSimpleName;
            this.value = value;
        }
    }

    private final Rule<T>[] rules;
    private final ConcurrentHashMap<Class<?>, Object> cache = new ConcurrentHashMap<>();
    private volatile Object cachedMappingEpoch;

    @SuppressWarnings("unchecked")
    private TlClassDispatch(List<Rule<T>> ruleList) {
        this.rules = ruleList.toArray(new Rule[0]);
    }

    public static <T> Builder<T> builder() {
        return new Builder<>();
    }

    public static final class Builder<T> {
        private final List<Rule<T>> list = new ArrayList<>();

        public Builder<T> add(String className, String fallbackSimpleName, T value) {
            if (value != null && ((className != null && !className.isEmpty())
                    || (fallbackSimpleName != null && !fallbackSimpleName.isEmpty()))) {
                list.add(new Rule<>(className, fallbackSimpleName, value));
            }
            return this;
        }

        public TlClassDispatch<T> build() {
            return new TlClassDispatch<>(list);
        }
    }

    private void syncEpoch() {
        Object cur = ObfuscationManager.peekCurrent();
        if (cur != cachedMappingEpoch) {
            synchronized (this) {
                if (cur != cachedMappingEpoch) {
                    cache.clear();
                    cachedMappingEpoch = cur;
                }
            }
        }
    }

    @SuppressWarnings("unchecked")
    public T classify(Object tlObj) {
        if (tlObj == null) return null;
        syncEpoch();
        Class<?> cls = tlObj.getClass();
        Object cached = cache.get(cls);
        if (cached != null) {
            return cached == NONE_SENTINEL ? null : (T) cached;
        }
        T matched = null;
        for (int i = 0; i < rules.length; i++) {
            Rule<T> r = rules[i];
            if (ClassLoad.isTlInstance(tlObj, r.className, r.fallbackSimpleName)) {
                matched = r.value;
                break;
            }
        }
        cache.putIfAbsent(cls, matched != null ? matched : NONE_SENTINEL);
        return matched;
    }

    public void clearCache() {
        cache.clear();
    }

    /**
     * Multi-flag O(1) TL classifier returning an OR-combined integer bitmask for a concrete class.
     */
    public static final class Bitmask {

        private static final class BitRule {
            final String className;
            final String fallbackSimpleName;
            final int bit;

            BitRule(String className, String fallbackSimpleName, int bit) {
                this.className = className;
                this.fallbackSimpleName = fallbackSimpleName;
                this.bit = bit;
            }
        }

        private final BitRule[] rules;
        private final ConcurrentHashMap<Class<?>, Integer> cache = new ConcurrentHashMap<>();
        private volatile Object cachedMappingEpoch;

        private Bitmask(List<BitRule> ruleList) {
            this.rules = ruleList.toArray(new BitRule[0]);
        }

        public static BitmaskBuilder builder() {
            return new BitmaskBuilder();
        }

        public static final class BitmaskBuilder {
            private final List<BitRule> list = new ArrayList<>();

            public BitmaskBuilder add(String className, String fallbackSimpleName, int bit) {
                if (bit != 0 && ((className != null && !className.isEmpty())
                        || (fallbackSimpleName != null && !fallbackSimpleName.isEmpty()))) {
                    list.add(new BitRule(className, fallbackSimpleName, bit));
                }
                return this;
            }

            public Bitmask build() {
                return new Bitmask(list);
            }
        }

        private void syncEpoch() {
            Object cur = ObfuscationManager.peekCurrent();
            if (cur != cachedMappingEpoch) {
                synchronized (this) {
                    if (cur != cachedMappingEpoch) {
                        cache.clear();
                        cachedMappingEpoch = cur;
                    }
                }
            }
        }

        public int classifyMask(Object tlObj) {
            if (tlObj == null) return 0;
            syncEpoch();
            Class<?> cls = tlObj.getClass();
            Integer cached = cache.get(cls);
            if (cached != null) {
                return cached;
            }
            int mask = 0;
            for (int i = 0; i < rules.length; i++) {
                BitRule r = rules[i];
                if (ClassLoad.isTlInstance(tlObj, r.className, r.fallbackSimpleName)) {
                    mask |= r.bit;
                }
            }
            cache.putIfAbsent(cls, mask);
            return mask;
        }

        public void clearCache() {
            cache.clear();
        }
    }
}
