package com.magiii.televipnext.telegram.obfuscate.struct;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.MappingKeys;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ClientObfuscationData {

    private final Map<String, String> classMap = new HashMap<>();
    private final Map<String, String> fieldMap = new HashMap<>();
    private final Map<String, String> methodMap = new HashMap<>();
    private final Map<String, String> tlDiscriminatorMap = new HashMap<>();
    private final List<String> mappingMisses = new ArrayList<>();

    public static ClientObfuscationData fromMaps(
            Map<String, String> classes,
            Map<String, String> fields,
            Map<String, String> methods,
            Map<String, String> tlDiscriminators) {
        return fromMaps(classes, fields, methods, tlDiscriminators, null);
    }

    public static ClientObfuscationData fromMaps(
            Map<String, String> classes,
            Map<String, String> fields,
            Map<String, String> methods,
            Map<String, String> tlDiscriminators,
            Collection<String> misses) {
        ClientObfuscationData data = new ClientObfuscationData();
        copyValidEntries(classes, data.classMap);
        copyValidEntries(fields, data.fieldMap);
        copyValidEntries(methods, data.methodMap);
        copyValidEntries(tlDiscriminators, data.tlDiscriminatorMap);
        if (misses != null) {
            for (String m : misses) {
                if (m != null && !m.isEmpty()) {
                    data.mappingMisses.add(m);
                }
            }
        }
        return data;
    }

    private static void copyValidEntries(Map<String, String> src, Map<String, String> dest) {
        if (src == null || src.isEmpty()) return;
        for (Map.Entry<String, String> e : src.entrySet()) {
            if (e.getKey() != null && e.getValue() != null) {
                dest.put(e.getKey(), e.getValue());
            }
        }
    }

    public static ClientObfuscationData parse(String clientJson) {
        if (clientJson == null || clientJson.trim().isEmpty()) {
            return null;
        }
        ClientObfuscationData data = new ClientObfuscationData();
        try {
            JsonElement rootEl = JsonParser.parseString(clientJson);
            if (!rootEl.isJsonObject()) {
                return null;
            }
            JsonObject root = rootEl.getAsJsonObject();
            data.parseKeyValueArray(optArray(root, "classes"), "r", data.classMap);
            data.parseMembers(optArray(root, "fields"), data.fieldMap);
            data.parseMembers(optArray(root, "methods"), data.methodMap);
            data.parseKeyValueArray(optArray(root, "tlDiscriminators"), "d", data.tlDiscriminatorMap);
            data.parseStringArray(optArray(root, "misses"), data.mappingMisses);
            return data;
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    private static JsonArray optArray(JsonObject root, String key) {
        JsonElement el = root.get(key);
        return (el != null && el.isJsonArray()) ? el.getAsJsonArray() : null;
    }

    private static String optString(JsonObject obj, String key) {
        JsonElement el = obj.get(key);
        return (el != null && el.isJsonPrimitive() && el.getAsJsonPrimitive().isString())
                ? el.getAsString()
                : null;
    }

    private void parseKeyValueArray(JsonArray arr, String valueKey, Map<String, String> target) {
        if (arr == null) return;
        for (JsonElement el : arr) {
            if (!el.isJsonObject()) continue;
            JsonObject o = el.getAsJsonObject();
            String original = optString(o, "o");
            String value = optString(o, valueKey);
            if (original != null && value != null) {
                target.put(original, value);
            }
        }
    }

    private void parseStringArray(JsonArray arr, List<String> target) {
        if (arr == null) return;
        for (JsonElement el : arr) {
            if (el != null && el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()) {
                String s = el.getAsString();
                if (!s.isEmpty()) {
                    target.add(s);
                }
            }
        }
    }

    private void parseMembers(JsonArray arr, Map<String, String> target) {
        if (arr == null) return;
        for (JsonElement el : arr) {
            if (!el.isJsonObject()) continue;
            JsonObject o = el.getAsJsonObject();
            String className = optString(o, "c");
            String original = optString(o, "o");
            String resolved = optString(o, "r");
            if (className != null && original != null && resolved != null) {
                target.put(MappingKeys.memberKey(className, original), resolved);
            }
        }
    }

    public String resolveClass(String original) {
        return classMap.getOrDefault(original, original);
    }

    public String resolveMethod(String className, String original) {
        return methodMap.getOrDefault(MappingKeys.memberKey(className, original), original);
    }

    public String resolveField(String className, String original) {
        return fieldMap.getOrDefault(MappingKeys.memberKey(className, original), original);
    }

    /** Returns {@code fieldName:intValue} for R8-merged TL classes, or {@code null} if unmerged. */
    public String resolveTlDiscriminator(String originalClass) {
        return tlDiscriminatorMap.get(originalClass);
    }

    public int getClassCount() {
        return classMap.size();
    }

    public int getMethodCount() {
        return methodMap.size();
    }

    public int getFieldCount() {
        return fieldMap.size();
    }

    public int getTlDiscriminatorCount() {
        return tlDiscriminatorMap.size();
    }

    public boolean isEmpty() {
        return classMap.isEmpty() && methodMap.isEmpty() && fieldMap.isEmpty();
    }

    public List<String> getMappingMisses() {
        return Collections.unmodifiableList(new ArrayList<>(mappingMisses));
    }

    public int getMappingMissCount() {
        return mappingMisses.size();
    }
}