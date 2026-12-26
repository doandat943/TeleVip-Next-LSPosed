package com.magiii.televipnext.core.classes;

import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Epoch-synced O(1) TL runtime class classifier replacing long linear {@code ClassLoad.isTlInstance}
 * chains on hot RPC and update paths. For R8 horizontally-merged TL classes that carry a
 * discriminator field, caches only the narrow matching candidate rules for that runtime class
 * and evaluates {@link ClassLoad#isTlInstance} per instance instead of poisoning the class cache.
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

    private static final class DiscriminatedSlot<T> {
        final Rule<T>[] candidates;

        DiscriminatedSlot(Rule<T>[] candidates) {
            this.candidates = candidates;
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

    private static final int CLASS_MATCH_NONE = 0;
    private static final int CLASS_MATCH_UNCONDITIONAL = 1;
    private static final int CLASS_MATCH_DISCRIMINATED = 2;

    private static int matchRuleClass(Class<?> cls, String className, String fallbackSimpleName) {
        Class<?> mapped = ClassLoad.getClass(className, Utils.classLoader, false);
        if (mapped != null) {
            String disc = Obfuscate.getTlDiscriminator(className);
            if (disc != null) {
                return cls.equals(mapped) ? CLASS_MATCH_DISCRIMINATED : CLASS_MATCH_NONE;
            }
            return mapped.isAssignableFrom(cls) ? CLASS_MATCH_UNCONDITIONAL : CLASS_MATCH_NONE;
        }
        if (!ClientManager.isTgnetObfuscated()
                && fallbackSimpleName != null
                && cls.getName().contains(fallbackSimpleName)) {
            return CLASS_MATCH_UNCONDITIONAL;
        }
        return CLASS_MATCH_NONE;
    }

    private static <T> T evaluateSlot(DiscriminatedSlot<T> slot, Object tlObj) {
        Rule<T>[] candidates = slot.candidates;
        for (int i = 0; i < candidates.length; i++) {
            Rule<T> r = candidates[i];
            if (ClassLoad.isTlInstance(tlObj, r.className, r.fallbackSimpleName)) {
                return r.value;
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    public T classify(Object tlObj) {
        if (tlObj == null) return null;
        syncEpoch();
        Class<?> cls = tlObj.getClass();
        Object cached = cache.get(cls);
        if (cached != null) {
            if (cached == NONE_SENTINEL) return null;
            if (cached instanceof DiscriminatedSlot) {
                return evaluateSlot((DiscriminatedSlot<T>) cached, tlObj);
            }
            return (T) cached;
        }
        List<Rule<T>> candidates = null;
        boolean hasDiscriminated = false;
        for (int i = 0; i < rules.length; i++) {
            Rule<T> r = rules[i];
            int match = matchRuleClass(cls, r.className, r.fallbackSimpleName);
            if (match == CLASS_MATCH_NONE) continue;
            if (candidates == null) candidates = new ArrayList<>(2);
            candidates.add(r);
            if (match == CLASS_MATCH_DISCRIMINATED) {
                hasDiscriminated = true;
            } else {
                // First unconditional rule shadows any later rules for this runtime class.
                break;
            }
        }
        if (candidates == null) {
            cache.putIfAbsent(cls, NONE_SENTINEL);
            return null;
        }
        if (!hasDiscriminated) {
            T val = candidates.get(0).value;
            cache.putIfAbsent(cls, val);
            return val;
        }
        DiscriminatedSlot<T> slot = new DiscriminatedSlot<>(candidates.toArray(new Rule[0]));
        cache.putIfAbsent(cls, slot);
        return evaluateSlot(slot, tlObj);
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

        private static final class BitDiscriminatedSlot {
            final BitRule[] candidates;

            BitDiscriminatedSlot(BitRule[] candidates) {
                this.candidates = candidates;
            }
        }

        private final BitRule[] rules;
        private final ConcurrentHashMap<Class<?>, Object> cache = new ConcurrentHashMap<>();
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

        private static int evaluateBitSlot(BitDiscriminatedSlot slot, Object tlObj) {
            int mask = 0;
            BitRule[] candidates = slot.candidates;
            for (int i = 0; i < candidates.length; i++) {
                BitRule r = candidates[i];
                if (ClassLoad.isTlInstance(tlObj, r.className, r.fallbackSimpleName)) {
                    mask |= r.bit;
                }
            }
            return mask;
        }

        public int classifyMask(Object tlObj) {
            if (tlObj == null) return 0;
            syncEpoch();
            Class<?> cls = tlObj.getClass();
            Object cached = cache.get(cls);
            if (cached != null) {
                if (cached instanceof BitDiscriminatedSlot) {
                    return evaluateBitSlot((BitDiscriminatedSlot) cached, tlObj);
                }
                return (Integer) cached;
            }
            List<BitRule> candidates = null;
            boolean hasDiscriminated = false;
            int unconditionalMask = 0;
            for (int i = 0; i < rules.length; i++) {
                BitRule r = rules[i];
                int match = matchRuleClass(cls, r.className, r.fallbackSimpleName);
                if (match == CLASS_MATCH_NONE) continue;
                if (candidates == null) candidates = new ArrayList<>(2);
                candidates.add(r);
                if (match == CLASS_MATCH_DISCRIMINATED) {
                    hasDiscriminated = true;
                } else {
                    unconditionalMask |= r.bit;
                }
            }
            if (!hasDiscriminated) {
                cache.putIfAbsent(cls, unconditionalMask);
                return unconditionalMask;
            }
            BitDiscriminatedSlot slot = new BitDiscriminatedSlot(candidates.toArray(new BitRule[0]));
            cache.putIfAbsent(cls, slot);
            return evaluateBitSlot(slot, tlObj);
        }

        public void clearCache() {
            cache.clear();
        }
    }
}
