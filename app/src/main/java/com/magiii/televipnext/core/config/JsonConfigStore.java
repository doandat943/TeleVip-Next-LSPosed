package com.magiii.televipnext.core.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.magiii.televipnext.core.logging.Logger;

import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * Unified cached, versioned, observable, and test-resettable JSON configuration store.
 * <p>
 * Eliminates boilerplate caching, listener lists, version counters, mirror boolean syncing,
 * and Gson serialization duplicated across feature {@code *Config} stores.
 */
public final class JsonConfigStore<T> {

    public interface StorageAdapter {
        default boolean isReady() {
            return true;
        }

        String readJson();

        boolean writeJson(String json);

        default void writeMirrorEnabled(boolean enabled) {}
    }

    private static final Gson DEFAULT_GSON = new GsonBuilder().disableHtmlEscaping().create();

    private final Class<T> stateClass;
    private final Gson gson;
    private final StorageAdapter defaultStorage;
    private final Supplier<T> defaultFactory;
    private final UnaryOperator<T> copyFn;
    private final Consumer<T> normalizer;
    private final UnaryOperator<T> afterLoad;
    private final UnaryOperator<T> beforeSave;
    private final Function<String, T> customParser;
    private final Function<T, String> customSerializer;
    private final Predicate<T> mirrorEnabledExtractor;

    private final AtomicInteger version = new AtomicInteger(1);
    private final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();

    private volatile StorageAdapter testStorage;
    private volatile boolean testInMemoryOnly;
    private volatile T cachedState;

    private JsonConfigStore(Builder<T> b) {
        this.stateClass = b.stateClass;
        this.gson = b.gson != null ? b.gson : DEFAULT_GSON;
        this.defaultStorage = b.storage;
        this.defaultFactory = b.defaultFactory;
        this.copyFn = b.copyFn;
        this.normalizer = b.normalizer;
        this.afterLoad = b.afterLoad;
        this.beforeSave = b.beforeSave;
        this.customParser = b.customParser;
        this.customSerializer = b.customSerializer;
        this.mirrorEnabledExtractor = b.mirrorEnabledExtractor;
    }

    /** Storage adapter backed by the shared {@link ConfigPreferences} store. */
    public static StorageAdapter configPrefsStorage(final String jsonKey, final String mirrorBoolKey) {
        return new StorageAdapter() {
            @Override
            public boolean isReady() {
                return ConfigPreferences.isInitialized();
            }

            @Override
            public String readJson() {
                if (!ConfigPreferences.isInitialized()) return null;
                return ConfigPreferences.getString(jsonKey);
            }

            @Override
            public boolean writeJson(String json) {
                if (!ConfigPreferences.isInitialized()) return false;
                ConfigPreferences.putString(jsonKey, json);
                return true;
            }

            @Override
            public void writeMirrorEnabled(boolean enabled) {
                if (mirrorBoolKey != null && ConfigPreferences.isInitialized()) {
                    ConfigPreferences.putBoolean(mirrorBoolKey, enabled);
                }
            }
        };
    }

    /** In-memory storage adapter for deterministic pure-JVM unit tests. */
    public static final class InMemoryStorage implements StorageAdapter {
        private volatile String json;
        private volatile Boolean mirrorEnabled;

        @Override
        public String readJson() {
            return json;
        }

        @Override
        public boolean writeJson(String json) {
            this.json = json;
            return true;
        }

        @Override
        public void writeMirrorEnabled(boolean enabled) {
            this.mirrorEnabled = enabled;
        }

        public Boolean getMirrorEnabled() {
            return mirrorEnabled;
        }
    }

    public T get() {
        T current = cachedState;
        if (current != null) return current;
        synchronized (this) {
            current = cachedState;
            if (current != null) return current;
            StorageAdapter storage = activeStorage();
            if (!storage.isReady()) {
                return createDefault();
            }
            current = loadInternal();
            cachedState = current;
            return current;
        }
    }

    public T getCopy() {
        return cloneState(get());
    }

    public boolean save(T state) {
        boolean saved;
        synchronized (this) {
            saved = saveLocked(state);
        }
        if (saved) {
            notifyListeners();
        }
        return saved;
    }

    public T update(Consumer<T> mutator) {
        boolean saved;
        T result;
        synchronized (this) {
            T copy = getCopy();
            if (mutator != null) {
                mutator.accept(copy);
            }
            saved = saveLocked(copy);
            result = get();
        }
        if (saved) {
            notifyListeners();
        }
        return result;
    }

    public boolean updateIfChanged(Predicate<T> mutator) {
        if (mutator == null) return false;
        boolean saved = false;
        synchronized (this) {
            T copy = getCopy();
            if (mutator.test(copy)) {
                saved = saveLocked(copy);
            }
        }
        if (saved) {
            notifyListeners();
        }
        return saved;
    }

    private boolean saveLocked(T state) {
        T working = state != null ? cloneState(state) : createDefault();
        if (normalizer != null) {
            normalizer.accept(working);
        }
        try {
            T toPersist = beforeSave != null ? beforeSave.apply(cloneState(working)) : working;
            String json = customSerializer != null
                    ? customSerializer.apply(toPersist)
                    : gson.toJson(toPersist);
            if (!testInMemoryOnly || testStorage != null) {
                StorageAdapter storage = activeStorage();
                if (!storage.writeJson(json)) {
                    return false;
                }
                if (mirrorEnabledExtractor != null) {
                    storage.writeMirrorEnabled(mirrorEnabledExtractor.test(working));
                }
            }
            cachedState = working;
            version.incrementAndGet();
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    public T parseFromJson(String json) {
        if (json == null || json.trim().isEmpty()) return null;
        try {
            T parsed = customParser != null
                    ? customParser.apply(json)
                    : gson.fromJson(json, stateClass);
            if (parsed == null) return null;
            if (afterLoad != null) {
                parsed = afterLoad.apply(parsed);
            }
            if (parsed != null && normalizer != null) {
                normalizer.accept(parsed);
            }
            return parsed;
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    public String toJson(T state) {
        T working = state != null ? cloneState(state) : createDefault();
        if (normalizer != null) {
            normalizer.accept(working);
        }
        return customSerializer != null ? customSerializer.apply(working) : gson.toJson(working);
    }

    public void invalidateCache() {
        synchronized (this) {
            cachedState = null;
            version.incrementAndGet();
        }
        notifyListeners();
    }

    public int getVersion() {
        return version.get();
    }

    public void addListener(Runnable listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(Runnable listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    /** Forces an immediate reload from backing storage and notifies listeners. */
    public void reloadFromStorage() {
        synchronized (this) {
            cachedState = loadInternal();
            version.incrementAndGet();
        }
        notifyListeners();
    }

    /** Injects a deterministic in-memory state (or {@code null} to clear cache) for JVM unit tests. */
    public synchronized void setStateForTests(T state) {
        this.testInMemoryOnly = (state != null);
        if (state != null) {
            T copy = cloneState(state);
            if (normalizer != null) {
                normalizer.accept(copy);
            }
            cachedState = copy;
        } else {
            cachedState = null;
        }
        version.incrementAndGet();
    }

    /** Overrides backing storage for unit tests and clears cached state. */
    public synchronized void setTestStorage(StorageAdapter override) {
        this.testStorage = override;
        this.testInMemoryOnly = false;
        this.cachedState = null;
        this.version.set(1);
    }

    /** Resets test storage, cache, version, and listeners between unit tests. */
    public synchronized void resetForTests() {
        this.testStorage = null;
        this.testInMemoryOnly = false;
        this.cachedState = null;
        this.version.set(1);
        this.listeners.clear();
    }

    private StorageAdapter activeStorage() {
        StorageAdapter override = testStorage;
        return override != null ? override : defaultStorage;
    }

    private T loadInternal() {
        T loaded = null;
        try {
            String raw = activeStorage().readJson();
            if (raw != null && !raw.trim().isEmpty()) {
                loaded = parseFromJson(raw);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
        if (loaded == null) {
            loaded = createDefault();
        }
        if (normalizer != null) {
            normalizer.accept(loaded);
        }
        return loaded;
    }

    private T createDefault() {
        T state = defaultFactory.get();
        if (normalizer != null) {
            normalizer.accept(state);
        }
        return state;
    }

    private T cloneState(T src) {
        if (src == null) return createDefault();
        if (copyFn != null) {
            T copied = copyFn.apply(src);
            if (copied != null) return copied;
        }
        try {
            T roundTrip = gson.fromJson(gson.toJson(src), stateClass);
            if (roundTrip != null) return roundTrip;
        } catch (Throwable ignored) {}
        return src;
    }

    private void notifyListeners() {
        for (Runnable r : listeners) {
            try {
                r.run();
            } catch (Throwable ignored) {}
        }
    }

    public static <T> Builder<T> builder(
            Class<T> stateClass, StorageAdapter storage, Supplier<T> defaultFactory) {
        return new Builder<>(stateClass, storage, defaultFactory);
    }

    public static final class Builder<T> {
        private final Class<T> stateClass;
        private final StorageAdapter storage;
        private final Supplier<T> defaultFactory;
        private Gson gson;
        private UnaryOperator<T> copyFn;
        private Consumer<T> normalizer;
        private UnaryOperator<T> afterLoad;
        private UnaryOperator<T> beforeSave;
        private Function<String, T> customParser;
        private Function<T, String> customSerializer;
        private Predicate<T> mirrorEnabledExtractor;

        private Builder(Class<T> stateClass, StorageAdapter storage, Supplier<T> defaultFactory) {
            if (stateClass == null || storage == null || defaultFactory == null) {
                throw new IllegalArgumentException("stateClass, storage, and defaultFactory are required");
            }
            this.stateClass = stateClass;
            this.storage = storage;
            this.defaultFactory = defaultFactory;
        }

        public Builder<T> gson(Gson gson) {
            this.gson = gson;
            return this;
        }

        public Builder<T> copy(UnaryOperator<T> copyFn) {
            this.copyFn = copyFn;
            return this;
        }

        public Builder<T> normalizer(Consumer<T> normalizer) {
            this.normalizer = normalizer;
            return this;
        }

        public Builder<T> afterLoad(UnaryOperator<T> afterLoad) {
            this.afterLoad = afterLoad;
            return this;
        }

        public Builder<T> beforeSave(UnaryOperator<T> beforeSave) {
            this.beforeSave = beforeSave;
            return this;
        }

        public Builder<T> customParser(Function<String, T> customParser) {
            this.customParser = customParser;
            return this;
        }

        public Builder<T> customSerializer(Function<T, String> customSerializer) {
            this.customSerializer = customSerializer;
            return this;
        }

        public Builder<T> mirrorEnabled(Predicate<T> mirrorEnabledExtractor) {
            this.mirrorEnabledExtractor = mirrorEnabledExtractor;
            return this;
        }

        public JsonConfigStore<T> build() {
            return new JsonConfigStore<>(this);
        }
    }

    // -------------------------------------------------------------------------
    // Shared defensive Gson parsing helpers
    // -------------------------------------------------------------------------

    public static JsonObject parseObject(String json) {
        if (json == null || json.trim().isEmpty()) return null;
        try {
            JsonElement el = JsonParser.parseString(json);
            return el != null && el.isJsonObject() ? el.getAsJsonObject() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean optBool(JsonObject o, String key, boolean def) {
        if (o == null || !o.has(key) || o.get(key).isJsonNull()) return def;
        try { return o.get(key).getAsBoolean(); } catch (Throwable ignored) { return def; }
    }

    public static int optInt(JsonObject o, String key, int def) {
        if (o == null || !o.has(key) || o.get(key).isJsonNull()) return def;
        try { return o.get(key).getAsInt(); } catch (Throwable ignored) { return def; }
    }

    public static long optLong(JsonObject o, String key, long def) {
        if (o == null || !o.has(key) || o.get(key).isJsonNull()) return def;
        try { return o.get(key).getAsLong(); } catch (Throwable ignored) { return def; }
    }

    public static String optString(JsonObject o, String key, String def) {
        if (o == null || !o.has(key) || o.get(key).isJsonNull()) return def;
        try { return o.get(key).getAsString(); } catch (Throwable ignored) { return def; }
    }
}
