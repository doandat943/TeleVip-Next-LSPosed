package com.magiii.televipnext.telegram.obfuscate.auto;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.os.Build;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.magiii.televipnext.core.logging.DiagnosticLogBuffer;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.struct.ClientObfuscationData;

import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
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
    private static final String KEY_APK_FINGERPRINT = "apkFingerprint";
    private static final String KEY_MAPPING_JSON = "mappingJson";
    private static final int SCHEMA_VERSION = 278;

    private static volatile String lastMappingSource = "uninitialized";
    private static volatile long lastResolveDurationMs = -1L;

    public static String getLastMappingSource() {
        return lastMappingSource;
    }

    public static long getLastResolveDurationMs() {
        return lastResolveDurationMs;
    }

    private final Map<String, String> classMap = new HashMap<>();
    private final Map<String, String> fieldMap = new HashMap<>();
    private final Map<String, String> methodMap = new HashMap<>();
    private final Map<String, String> tlDiscriminatorMap = new HashMap<>();
    private final Set<String> mappingMisses = new LinkedHashSet<>();

    public static ClientObfuscationData resolveOrLoadCache(Context context, String sourceDir, ClassLoader classLoader) {
        if (context == null || sourceDir == null) return null;

        PackageInfo packageInfo = fetchPackageInfo(context);
        String[] apkPaths = collectApkPaths(context, sourceDir);
        long versionCode = packageInfo != null ? getVersionCode(packageInfo) : -1L;
        String fingerprint = buildApkFingerprint(packageInfo, apkPaths);
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);

        if (versionCode > 0
                && !fingerprint.isEmpty()
                && prefs.getInt(KEY_SCHEMA_VER, 0) == SCHEMA_VERSION
                && prefs.getLong(KEY_VERSION_CODE, -1L) == versionCode
                && fingerprint.equals(prefs.getString(KEY_APK_FINGERPRINT, null))) {
            String cached = prefs.getString(KEY_MAPPING_JSON, null);
            if (cached != null && !cached.isEmpty()) {
                ClientObfuscationData data = ClientObfuscationData.parse(cached);
                if (data != null && !data.isEmpty()) {
                    lastMappingSource = "cache";
                    lastResolveDurationMs = 0L;
                    String msg = "AutoMapping: cache hit (v=" + versionCode + ", C:" + data.getClassCount()
                            + ", M:" + data.getMethodCount() + ", F:" + data.getFieldCount() + ")";
                    Logger.l(msg);
                    DiagnosticLogBuffer.recordBreadcrumbDefault("AutoMapping",
                            "Cache hit v=" + versionCode + " (C:" + data.getClassCount()
                            + ", Miss:" + data.getMappingMissCount() + ")");
                    return data;
                }
            }
        }

        if (isSecondaryProcess()) {
            lastMappingSource = "secondary-skip";
            Logger.l("AutoMappingResolver: secondary process skipping DEX scan");
            DiagnosticLogBuffer.recordBreadcrumbDefault("AutoMapping", "Secondary process skipped scan");
            return null;
        }

        long t0 = System.currentTimeMillis();
        try {
            AutoMappingResolver resolver = new AutoMappingResolver();
            ClientObfuscationData data = resolver.resolveData(apkPaths, classLoader);
            if (data == null || data.isEmpty()) {
                lastMappingSource = "empty-scan";
                lastResolveDurationMs = Math.max(0L, System.currentTimeMillis() - t0);
                Logger.w("AutoMappingResolver: DEX scan yielded empty mappings; skipping cache write");
                DiagnosticLogBuffer.recordBreadcrumbDefault("AutoMapping", "Empty DEX scan");
                return null;
            }
            long elapsed = Math.max(0L, System.currentTimeMillis() - t0);
            lastMappingSource = "dex-scan";
            lastResolveDurationMs = elapsed;
            String json = resolver.serializeToJson();
            if (versionCode > 0 && !fingerprint.isEmpty() && json != null) {
                prefs.edit()
                        .putLong(KEY_VERSION_CODE, versionCode)
                        .putInt(KEY_SCHEMA_VER, SCHEMA_VERSION)
                        .putString(KEY_APK_FINGERPRINT, fingerprint)
                        .putString(KEY_MAPPING_JSON, json)
                        .apply();
                String resolvedSummary = "resolved " + resolver.classMap.size() + " classes, "
                        + resolver.methodMap.size() + " methods, " + resolver.fieldMap.size()
                        + " fields, " + resolver.tlDiscriminatorMap.size() + " tlDiscriminators in "
                        + elapsed + "ms (v=" + versionCode + ", Miss:" + resolver.mappingMisses.size() + ")";
                Logger.l("AutoMappingResolver: " + resolvedSummary);
                DiagnosticLogBuffer.recordBreadcrumbDefault("AutoMapping", resolvedSummary);
            }
            return data;
        } catch (Throwable t) {
            lastMappingSource = "error:" + t.getClass().getSimpleName();
            lastResolveDurationMs = Math.max(0L, System.currentTimeMillis() - t0);
            Logger.e(t);
        }
        return null;
    }

    private static boolean isSecondaryProcess() {
        try {
            if (Build.VERSION.SDK_INT >= 28) {
                String proc = Application.getProcessName();
                if (proc != null && !proc.isEmpty()) {
                    return proc.indexOf(':') >= 0;
                }
            }
        } catch (Throwable ignored) {}
        try (FileInputStream fis = new FileInputStream("/proc/self/cmdline")) {
            byte[] buf = new byte[256];
            int n = fis.read(buf);
            if (n > 0) {
                int end = 0;
                while (end < n && buf[end] != 0) end++;
                String proc = new String(buf, 0, end, StandardCharsets.UTF_8).trim();
                return proc.indexOf(':') >= 0;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static PackageInfo fetchPackageInfo(Context context) {
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String buildApkFingerprint(PackageInfo pi, String[] paths) {
        StringBuilder sb = new StringBuilder();
        sb.append(pi != null ? pi.lastUpdateTime : '0');
        for (String path : paths) {
            try {
                File f = new File(path);
                if (f.exists()) {
                    sb.append('|').append(f.length()).append(':').append(f.lastModified());
                }
            } catch (Throwable ignored) {}
        }
        return sb.toString();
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

    private static long getVersionCode(PackageInfo pi) {
        try {
            return pi.getLongVersionCode();
        } catch (Throwable t) {
            return -1L;
        }
    }

    private ClientObfuscationData resolveData(String[] apkPaths, ClassLoader classLoader) throws Exception {
        DexScanner scanner = new DexScanner(apkPaths);
        MappingContext ctx = new MappingContext(classMap, fieldMap, methodMap, tlDiscriminatorMap);
        MappingPipeline.resolveAll(ctx, scanner, classLoader);
        mappingMisses.clear();
        mappingMisses.addAll(ctx.missedSymbols);
        return ClientObfuscationData.fromMaps(classMap, fieldMap, methodMap, tlDiscriminatorMap, mappingMisses);
    }

    private String serializeToJson() {
        return serializeMapsToJson(classMap, fieldMap, methodMap, tlDiscriminatorMap, mappingMisses);
    }

    static String serializeMapsToJson(
            Map<String, String> classMap,
            Map<String, String> fieldMap,
            Map<String, String> methodMap,
            Map<String, String> tlDiscriminatorMap,
            Set<String> mappingMisses) {
        JsonObject root = new JsonObject();

        JsonArray clsArr = new JsonArray();
        if (classMap != null) {
            for (Map.Entry<String, String> e : classMap.entrySet()) {
                if (e.getKey() == null || e.getValue() == null) continue;
                JsonObject o = new JsonObject();
                o.addProperty("o", e.getKey());
                o.addProperty("r", e.getValue());
                clsArr.add(o);
            }
        }

        JsonArray fldArr = buildMemberArray(fieldMap);
        JsonArray mthArr = buildMemberArray(methodMap);

        JsonArray discArr = new JsonArray();
        if (tlDiscriminatorMap != null) {
            for (Map.Entry<String, String> e : tlDiscriminatorMap.entrySet()) {
                if (e.getKey() == null || e.getValue() == null) continue;
                JsonObject o = new JsonObject();
                o.addProperty("o", e.getKey());
                o.addProperty("d", e.getValue());
                discArr.add(o);
            }
        }

        root.add("classes", clsArr);
        root.add("fields", fldArr);
        root.add("methods", mthArr);
        root.add("tlDiscriminators", discArr);
        if (mappingMisses != null && !mappingMisses.isEmpty()) {
            JsonArray missArr = new JsonArray();
            for (String m : mappingMisses) {
                if (m != null && !m.isEmpty()) {
                    missArr.add(m);
                }
            }
            root.add("misses", missArr);
        }
        return root.toString();
    }

    private static JsonArray buildMemberArray(Map<String, String> map) {
        JsonArray arr = new JsonArray();
        if (map == null) return arr;
        for (Map.Entry<String, String> e : map.entrySet()) {
            if (e.getKey() == null || e.getValue() == null) continue;
            String[] parts = e.getKey().split("#", 2);
            if (parts.length < 2 || parts[0].isEmpty() || parts[1].isEmpty()) continue;
            JsonObject o = new JsonObject();
            o.addProperty("c", parts[0]);
            o.addProperty("o", parts[1]);
            o.addProperty("r", e.getValue());
            arr.add(o);
        }
        return arr;
    }
}
