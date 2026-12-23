package com.magiii.televipnext.embedded.bootstrap;

import android.app.Activity;
import android.app.AppComponentFactory;
import android.app.Application;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ContentProvider;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.util.Log;

import dalvik.system.InMemoryDexClassLoader;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Thin embedded entry factory injected into the target APK manifest.
 * Delegates component creation to the original AppComponentFactory while booting the
 * isolated TeleVip Next payload DEX before {@link Application#onCreate()}.
 */
public final class EmbeddedAppComponentFactory extends AppComponentFactory {

    private static final String TAG = "TeleVipNext";
    private static final String CONFIG_ASSET = "assets/televipnext/config.properties";
    private static final String PAYLOAD_PREFIX = "assets/televipnext/payload";
    private static final String PAYLOAD_SUFFIX = ".dex";
    private static final String ENTRY_CLASS = "com.magiii.televipnext.embedded.EmbeddedEntry";

    private static final AtomicBoolean INITIALIZED = new AtomicBoolean(false);

    private volatile AppComponentFactory delegate;
    private volatile String originalCertBase64 = "";

    @Override
    public ClassLoader instantiateClassLoader(ClassLoader cl, ApplicationInfo aInfo) {
        Properties props = readConfigProperties(aInfo != null ? aInfo.sourceDir : null);
        String origFactoryName = props.getProperty("originalAppComponentFactory", "").trim();
        String origPackageName = props.getProperty("originalPackageName", "").trim();
        originalCertBase64 = props.getProperty("originalCertBase64", "").trim();

        AppComponentFactory d = ensureDelegate(cl, origFactoryName);
        ClassLoader appCl = (d != null)
                ? d.instantiateClassLoader(cl, aInfo)
                : super.instantiateClassLoader(cl, aInfo);

        // Retry resolving delegate from appCl if it lives in the app DEX rather than parent cl.
        if (d == null && !origFactoryName.isEmpty()) {
            delegate = instantiateDelegate(appCl, origFactoryName);
        }

        if (aInfo != null && shouldInitInCurrentProcess(aInfo) && INITIALIZED.compareAndSet(false, true)) {
            initEmbeddedPayload(appCl, aInfo, originalCertBase64, origPackageName);
        }
        return appCl;
    }

    @Override
    public Application instantiateApplication(ClassLoader cl, String className)
            throws InstantiationException, IllegalAccessException, ClassNotFoundException {
        AppComponentFactory d = delegate;
        return d != null ? d.instantiateApplication(cl, className) : super.instantiateApplication(cl, className);
    }

    @Override
    public Activity instantiateActivity(ClassLoader cl, String className, Intent intent)
            throws InstantiationException, IllegalAccessException, ClassNotFoundException {
        AppComponentFactory d = delegate;
        return d != null ? d.instantiateActivity(cl, className, intent) : super.instantiateActivity(cl, className, intent);
    }

    @Override
    public BroadcastReceiver instantiateReceiver(ClassLoader cl, String className, Intent intent)
            throws InstantiationException, IllegalAccessException, ClassNotFoundException {
        AppComponentFactory d = delegate;
        return d != null ? d.instantiateReceiver(cl, className, intent) : super.instantiateReceiver(cl, className, intent);
    }

    @Override
    public Service instantiateService(ClassLoader cl, String className, Intent intent)
            throws InstantiationException, IllegalAccessException, ClassNotFoundException {
        AppComponentFactory d = delegate;
        return d != null ? d.instantiateService(cl, className, intent) : super.instantiateService(cl, className, intent);
    }

    @Override
    public ContentProvider instantiateProvider(ClassLoader cl, String className)
            throws InstantiationException, IllegalAccessException, ClassNotFoundException {
        AppComponentFactory d = delegate;
        return d != null ? d.instantiateProvider(cl, className) : super.instantiateProvider(cl, className);
    }

    private AppComponentFactory ensureDelegate(ClassLoader cl, String factoryName) {
        AppComponentFactory existing = delegate;
        if (existing != null) return existing;
        AppComponentFactory created = instantiateDelegate(cl, factoryName);
        if (created != null) {
            delegate = created;
        }
        return created;
    }

    private AppComponentFactory instantiateDelegate(ClassLoader cl, String factoryName) {
        if (cl == null || factoryName == null || factoryName.isEmpty()) return null;
        if (EmbeddedAppComponentFactory.class.getName().equals(factoryName)) return null;
        try {
            Class<?> cls = cl.loadClass(factoryName);
            if (!AppComponentFactory.class.isAssignableFrom(cls)) return null;
            return (AppComponentFactory) cls.getDeclaredConstructor().newInstance();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean shouldInitInCurrentProcess(ApplicationInfo aInfo) {
        if (aInfo == null) return false;
        try {
            if (android.os.Process.isIsolated()) {
                return false;
            }
            String processName = Application.getProcessName();
            if (processName == null || processName.isEmpty()) {
                processName = readProcCmdline();
            }
            if (processName != null && !processName.isEmpty()) {
                if (processName.contains(":") || processName.endsWith("_zygote")) {
                    return false;
                }
                if (aInfo.processName != null && !aInfo.processName.isEmpty()
                        && !processName.equals(aInfo.processName)) {
                    return false;
                }
            }
        } catch (Throwable ignored) {}
        return true;
    }

    private static String readProcCmdline() {
        try (java.io.FileInputStream in = new java.io.FileInputStream("/proc/self/cmdline")) {
            byte[] buf = new byte[128];
            int n = in.read(buf);
            if (n <= 0) return "";
            int end = 0;
            while (end < n && buf[end] != 0) end++;
            return new String(buf, 0, end, java.nio.charset.StandardCharsets.UTF_8).trim();
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static void initEmbeddedPayload(
            ClassLoader appCl, ApplicationInfo appInfo, String origCertBase64, String origPackageName) {
        try {
            String sourceDir = appInfo.sourceDir;
            if (sourceDir == null || sourceDir.isEmpty()) {
                Log.e(TAG, "Missing sourceDir on ApplicationInfo");
                return;
            }
            ByteBuffer[] dexBuffers = readPayloadDexBuffers(sourceDir);
            if (dexBuffers.length == 0) {
                Log.e(TAG, "No payload DEX entries found in " + sourceDir);
                return;
            }
            ClassLoader isolatedParent = new BridgeParentClassLoader(appCl);
            ClassLoader payloadCl = new InMemoryDexClassLoader(dexBuffers, isolatedParent);
            Class<?> entryCls = payloadCl.loadClass(ENTRY_CLASS);
            Method initMethod = entryCls.getMethod(
                    "init", ClassLoader.class, ApplicationInfo.class, String.class, String.class);
            initMethod.invoke(
                    null,
                    appCl,
                    appInfo,
                    origCertBase64 != null ? origCertBase64 : "",
                    origPackageName != null ? origPackageName : "");
        } catch (Throwable t) {
            Log.e(TAG, "Embedded payload initialization failed; continuing unhooked", t);
        }
    }

    private static Properties readConfigProperties(String sourceDir) {
        Properties props = new Properties();
        if (sourceDir == null || sourceDir.isEmpty()) return props;
        try (ZipFile zip = new ZipFile(sourceDir)) {
            ZipEntry entry = zip.getEntry(CONFIG_ASSET);
            if (entry != null) {
                try (InputStream in = zip.getInputStream(entry)) {
                    props.load(in);
                }
            }
        } catch (Throwable t) {
            Log.e(TAG, "Failed to read " + CONFIG_ASSET, t);
        }
        return props;
    }

    private static ByteBuffer[] readPayloadDexBuffers(String sourceDir) throws Exception {
        List<String> names = new ArrayList<>();
        try (ZipFile zip = new ZipFile(sourceDir)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                String name = entries.nextElement().getName();
                if (name.startsWith(PAYLOAD_PREFIX) && name.endsWith(PAYLOAD_SUFFIX)) {
                    names.add(name);
                }
            }
            Collections.sort(names, Comparator.comparingInt(EmbeddedAppComponentFactory::payloadIndex));
            ByteBuffer[] buffers = new ByteBuffer[names.size()];
            byte[] scratch = new byte[16 * 1024];
            for (int i = 0; i < names.size(); i++) {
                ZipEntry entry = zip.getEntry(names.get(i));
                ByteArrayOutputStream baos = new ByteArrayOutputStream(
                        entry.getSize() > 0 && entry.getSize() < Integer.MAX_VALUE
                                ? (int) entry.getSize()
                                : 65536);
                try (InputStream in = zip.getInputStream(entry)) {
                    int n;
                    while ((n = in.read(scratch)) != -1) {
                        baos.write(scratch, 0, n);
                    }
                }
                byte[] bytes = baos.toByteArray();
                ByteBuffer buf = ByteBuffer.allocateDirect(bytes.length);
                buf.put(bytes);
                buf.flip();
                buffers[i] = buf;
            }
            return buffers;
        }
    }

    private static int payloadIndex(String name) {
        String mid = name.substring(PAYLOAD_PREFIX.length(), name.length() - PAYLOAD_SUFFIX.length());
        if (mid.isEmpty()) return 1;
        try {
            return Integer.parseInt(mid);
        } catch (NumberFormatException ignored) {
            return Integer.MAX_VALUE;
        }
    }
}
