package com.magiii.televipnext.core.config;

import android.content.SharedPreferences;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ConfigPreferencesTest {

    static final class InMemorySharedPreferences implements SharedPreferences {
        final Map<String, Object> data = new LinkedHashMap<>();
        boolean failCommit = false;

        @Override
        public Map<String, ?> getAll() {
            return new LinkedHashMap<>(data);
        }

        @Override
        public String getString(String key, String defValue) {
            Object v = data.get(key);
            if (v == null) return defValue;
            if (!(v instanceof String)) throw new ClassCastException("Not String");
            return (String) v;
        }

        @Override
        @SuppressWarnings("unchecked")
        public Set<String> getStringSet(String key, Set<String> defValues) {
            Object v = data.get(key);
            return v instanceof Set<?> ? (Set<String>) v : defValues;
        }

        @Override
        public int getInt(String key, int defValue) {
            Object v = data.get(key);
            if (v == null) return defValue;
            if (!(v instanceof Integer)) throw new ClassCastException("Not int");
            return (Integer) v;
        }

        @Override
        public long getLong(String key, long defValue) {
            Object v = data.get(key);
            if (v == null) return defValue;
            if (!(v instanceof Long)) throw new ClassCastException("Not long");
            return (Long) v;
        }

        @Override
        public float getFloat(String key, float defValue) {
            Object v = data.get(key);
            return v instanceof Float ? (Float) v : defValue;
        }

        @Override
        public boolean getBoolean(String key, boolean defValue) {
            Object v = data.get(key);
            if (v == null) return defValue;
            if (!(v instanceof Boolean)) throw new ClassCastException("Not boolean");
            return (Boolean) v;
        }

        @Override
        public boolean contains(String key) {
            return data.containsKey(key);
        }

        @Override
        public Editor edit() {
            return new Editor() {
                private boolean clearFirst = false;
                private final Set<String> removals = new HashSet<>();
                private final Map<String, Object> puts = new HashMap<>();

                @Override
                public Editor putString(String key, String value) {
                    puts.put(key, value);
                    return this;
                }

                @Override
                public Editor putStringSet(String key, Set<String> values) {
                    puts.put(key, values);
                    return this;
                }

                @Override
                public Editor putInt(String key, int value) {
                    puts.put(key, value);
                    return this;
                }

                @Override
                public Editor putLong(String key, long value) {
                    puts.put(key, value);
                    return this;
                }

                @Override
                public Editor putFloat(String key, float value) {
                    puts.put(key, value);
                    return this;
                }

                @Override
                public Editor putBoolean(String key, boolean value) {
                    puts.put(key, value);
                    return this;
                }

                @Override
                public Editor remove(String key) {
                    removals.add(key);
                    puts.remove(key);
                    return this;
                }

                @Override
                public Editor clear() {
                    clearFirst = true;
                    puts.clear();
                    return this;
                }

                @Override
                public boolean commit() {
                    if (failCommit) return false;
                    apply();
                    return true;
                }

                @Override
                public void apply() {
                    if (clearFirst) data.clear();
                    for (String k : removals) data.remove(k);
                    data.putAll(puts);
                }
            };
        }

        @Override
        public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {}

        @Override
        public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {}
    }

    private InMemorySharedPreferences prefs;

    @Before
    public void setUp() {
        prefs = new InMemorySharedPreferences();
        ConfigPreferences.setSharedPreferencesForTests(prefs);
    }

    @After
    public void tearDown() {
        ConfigPreferences.setSharedPreferencesForTests(null);
    }

    @Test
    public void applyBatchWritesTypedValuesRemovesKeysAndPropagatesCommitFailure() {
        prefs.data.put("staleKey", "old");
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("boolKey", Boolean.TRUE);
        values.put("intKey", 42);
        values.put("longKey", 9876543210L);
        values.put("strKey", "hello");
        values.put(null, "ignored");

        assertTrue(ConfigPreferences.applyBatch(values, new HashSet<>(Arrays.asList("staleKey", null))));
        assertFalse(ConfigPreferences.contains("staleKey"));
        assertTrue(ConfigPreferences.getBoolean("boolKey"));
        assertEquals(42, ConfigPreferences.getInt("intKey"));
        assertEquals(9876543210L, ConfigPreferences.getLong("longKey"));
        assertEquals("hello", ConfigPreferences.getString("strKey"));

        Map<String, Object> snap = ConfigPreferences.getAllSnapshot();
        snap.put("externalMutation", "nope");
        assertFalse(ConfigPreferences.contains("externalMutation"));

        prefs.failCommit = true;
        assertFalse(ConfigPreferences.applyBatch(Collections.singletonMap("intKey", 99), null));
        assertEquals(42, ConfigPreferences.getInt("intKey"));
    }

    @Test
    public void classCastExceptionsAutoEvictCorruptTypedEntries() {
        prefs.data.put("wrongBool", "not-a-bool");
        prefs.data.put("wrongInt", Boolean.TRUE);
        prefs.data.put("wrongLong", "not-a-long");
        prefs.data.put("wrongString", 12345);

        assertFalse(ConfigPreferences.getBoolean("wrongBool"));
        assertFalse(ConfigPreferences.contains("wrongBool"));

        assertEquals(0, ConfigPreferences.getInt("wrongInt"));
        assertFalse(ConfigPreferences.contains("wrongInt"));

        assertEquals(0L, ConfigPreferences.getLong("wrongLong"));
        assertFalse(ConfigPreferences.contains("wrongLong"));

        assertNull(ConfigPreferences.getString("wrongString"));
        assertFalse(ConfigPreferences.contains("wrongString"));
    }

    @Test
    public void ghostRecordingMigrationInheritsMediaOnceAndStaysIdempotent() {
        prefs.data.put(com.magiii.televipnext.core.i18n.Keys.HideTypingMedia, Boolean.TRUE);
        com.magiii.televipnext.features.ghost.GhostConfig.ensureDefaultsIfNeeded();
        assertTrue(ConfigPreferences.getBoolean(com.magiii.televipnext.core.i18n.Keys.HideTypingRecording));

        // Explicit user opt-out must survive subsequent init passes
        ConfigPreferences.putBoolean(com.magiii.televipnext.core.i18n.Keys.HideTypingRecording, false);
        com.magiii.televipnext.features.ghost.GhostConfig.ensureDefaultsIfNeeded();
        assertFalse(ConfigPreferences.getBoolean(com.magiii.televipnext.core.i18n.Keys.HideTypingRecording));
    }

    @Test
    public void legacyLocalPremiumBooleanMigratesToSafeOnceAndNeverOverridesExplicitMode() {
        String key = com.magiii.televipnext.core.i18n.Keys.LocalPremium;
        String intKey = key + "Int";

        // Fresh install: no migration written, mode stays OFF
        assertEquals(com.magiii.televipnext.features.system.TelePremium.MODE_OFF,
                ConfigManager.migrateLegacyLocalPremiumPrefIfNeeded());
        assertFalse(ConfigPreferences.contains(intKey));

        // Legacy boolean true migrates once to MODE_SAFE (1)
        ConfigPreferences.putBoolean(key, true);
        assertEquals(com.magiii.televipnext.features.system.TelePremium.MODE_SAFE,
                ConfigManager.migrateLegacyLocalPremiumPrefIfNeeded());
        assertTrue(ConfigPreferences.contains(intKey));
        assertEquals(com.magiii.televipnext.features.system.TelePremium.MODE_SAFE,
                ConfigPreferences.getInt(intKey));

        // Real ConfigItem.PICKER backed by ConfigPreferences reads migrated mode cleanly
        ConfigItem saved = ConfigManager.localPremium;
        try {
            ConfigManager.localPremium = new ConfigItem(ConfigItem.PICKER, key, false, null);
            assertEquals(com.magiii.televipnext.features.system.TelePremium.MODE_SAFE,
                    com.magiii.televipnext.features.system.TelePremium.getMode());
            assertTrue(com.magiii.televipnext.features.system.TelePremium.isSafeMode());

            // Switching to Full and re-running migration preserves MODE_FULL
            ConfigManager.localPremium.setIntValue(com.magiii.televipnext.features.system.TelePremium.MODE_FULL);
            assertEquals(com.magiii.televipnext.features.system.TelePremium.MODE_FULL,
                    ConfigManager.migrateLegacyLocalPremiumPrefIfNeeded());
            assertTrue(com.magiii.televipnext.features.system.TelePremium.isFullMode());

            // Switching explicitly back to OFF must NOT be overridden back to Safe by stale legacy boolean
            ConfigManager.localPremium.setIntValue(com.magiii.televipnext.features.system.TelePremium.MODE_OFF);
            assertEquals(com.magiii.televipnext.features.system.TelePremium.MODE_OFF,
                    ConfigManager.migrateLegacyLocalPremiumPrefIfNeeded());
            assertEquals(com.magiii.televipnext.features.system.TelePremium.MODE_OFF,
                    com.magiii.televipnext.features.system.TelePremium.getMode());
        } finally {
            ConfigManager.localPremium = saved;
        }
    }
}
