package com.magiii.televipnext.telegram.obfuscate.auto;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;

import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.struct.ClientObfuscationData;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class AutoMappingResolver {

    private static final String PREFS_NAME = "TeleVipNext_AutoMap";
    private static final String KEY_VERSION_CODE = "versionCode";
    private static final String KEY_SCHEMA_VER = "schemaVersion";
    private static final String KEY_MAPPING_JSON = "mappingJson";
    private static final int SCHEMA_VERSION = 186;

    private final Map<String, String> classMap = new HashMap<>();
    private final Map<String, String> fieldMap = new HashMap<>();
    private final Map<String, String> methodMap = new HashMap<>();
    private final Map<String, String> tlDiscriminatorMap = new HashMap<>();
    private final Set<String> mappingMisses = new LinkedHashSet<>();

    public static ClientObfuscationData resolveOrLoadCache(Context context, String sourceDir, ClassLoader classLoader) {
        if (context == null || sourceDir == null) return null;

        long versionCode = getVersionCode(context);
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);

        if (versionCode > 0
                && prefs.getInt(KEY_SCHEMA_VER, 0) == SCHEMA_VERSION
                && prefs.getLong(KEY_VERSION_CODE, -1L) == versionCode) {
            String cached = prefs.getString(KEY_MAPPING_JSON, null);
            if (cached != null && !cached.isEmpty()) {
                ClientObfuscationData data = ClientObfuscationData.parse(cached);
                if (data != null) {
                    Logger.w("AutoMappingResolver: loaded cached mapping for versionCode=" + versionCode);
                    return data;
                }
            }
        }

        long t0 = System.currentTimeMillis();
        try {
            AutoMappingResolver resolver = new AutoMappingResolver();
            String[] apkPaths = collectApkPaths(context, sourceDir);
            ClientObfuscationData data = resolver.resolveData(apkPaths, classLoader);
            String json = resolver.serializeToJson();
            if (json != null) {
                prefs.edit()
                        .putLong(KEY_VERSION_CODE, versionCode)
                        .putInt(KEY_SCHEMA_VER, SCHEMA_VERSION)
                        .putString(KEY_MAPPING_JSON, json)
                        .apply();
                Logger.w("AutoMappingResolver: resolved " + resolver.classMap.size() + " classes, "
                        + resolver.methodMap.size() + " methods, " + resolver.fieldMap.size()
                        + " fields, " + resolver.tlDiscriminatorMap.size() + " tlDiscriminators in "
                        + (System.currentTimeMillis() - t0) + "ms (v=" + versionCode + ")");
            }
            return data;
        } catch (Throwable t) {
            Logger.e(t);
        }
        return null;
    }

    private static String[] collectApkPaths(Context context, String sourceDir) {
        List<String> paths = new ArrayList<>();
        if (sourceDir != null && !sourceDir.isEmpty()) {
            paths.add(sourceDir);
        }
        try {
            ApplicationInfo ai = context.getApplicationInfo();
            if (ai != null && ai.splitSourceDirs != null) {
                for (String split : ai.splitSourceDirs) {
                    if (split != null && !split.isEmpty() && !paths.contains(split)) {
                        paths.add(split);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return paths.toArray(new String[0]);
    }

    private static long getVersionCode(Context context) {
        try {
            PackageInfo pi = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return pi.getLongVersionCode();
        } catch (Throwable t) {
            return -1L;
        }
    }

    private ClientObfuscationData resolveData(String[] apkPaths, ClassLoader classLoader) throws Exception {
        DexScanner scanner = new DexScanner(apkPaths);
        MappingContext ctx = new MappingContext(classMap, fieldMap, methodMap, tlDiscriminatorMap);
        CoreMappingResolver.resolveAll(ctx, scanner, classLoader);
        mappingMisses.clear();
        mappingMisses.addAll(ctx.missedSymbols);
        return ClientObfuscationData.fromMaps(classMap, fieldMap, methodMap, tlDiscriminatorMap, mappingMisses);
    }

    private String serializeToJson() throws Exception {
        JSONObject root = new JSONObject();
        JSONArray clsArr = new JSONArray();
        for (Map.Entry<String, String> e : classMap.entrySet()) {
            JSONObject o = new JSONObject();
            o.put("o", e.getKey());
            o.put("r", e.getValue());
            clsArr.put(o);
        }
        JSONArray fldArr = new JSONArray();
        for (Map.Entry<String, String> e : fieldMap.entrySet()) {
            String[] parts = e.getKey().split("#", 2);
            JSONObject o = new JSONObject();
            o.put("c", parts[0]);
            o.put("o", parts[1]);
            o.put("r", e.getValue());
            fldArr.put(o);
        }
        JSONArray mthArr = new JSONArray();
        for (Map.Entry<String, String> e : methodMap.entrySet()) {
            String[] parts = e.getKey().split("#", 2);
            JSONObject o = new JSONObject();
            o.put("c", parts[0]);
            o.put("o", parts[1]);
            o.put("r", e.getValue());
            mthArr.put(o);
        }
        JSONArray discArr = new JSONArray();
        for (Map.Entry<String, String> e : tlDiscriminatorMap.entrySet()) {
            JSONObject o = new JSONObject();
            o.put("o", e.getKey());
            o.put("d", e.getValue());
            discArr.put(o);
        }

        root.put("classes", clsArr);
        root.put("fields", fldArr);
        root.put("methods", mthArr);
        root.put("tlDiscriminators", discArr);
        if (!mappingMisses.isEmpty()) {
            JSONArray missArr = new JSONArray();
            for (String m : mappingMisses) {
                missArr.put(m);
            }
            root.put("misses", missArr);
        }
        return root.toString();
    }
}
