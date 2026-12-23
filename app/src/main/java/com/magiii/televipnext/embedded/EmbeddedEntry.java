package com.magiii.televipnext.embedded;

import android.content.pm.ApplicationInfo;
import android.util.Log;

import com.magiii.televipnext.HookEntry;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.embedded.bootstrap.EmbeddedNativeBridge;
import com.magiii.televipnext.xposed.XposedCompat;

import org.lsposed.hiddenapibypass.HiddenApiBypass;

/**
 * Entry point invoked reflectively by {@code EmbeddedAppComponentFactory} inside the
 * isolated payload ClassLoader.
 */
public final class EmbeddedEntry {

    private static final String TAG = "TeleVipNext";

    private EmbeddedEntry() {}

    public static void init(ClassLoader hostClassLoader, ApplicationInfo appInfo, String origCertBase64) {
        init(hostClassLoader, appInfo, origCertBase64, "");
    }

    public static void init(
            ClassLoader hostClassLoader,
            ApplicationInfo appInfo,
            String origCertBase64,
            String origPackageName) {
        if (hostClassLoader == null || appInfo == null) {
            Log.e(TAG, "EmbeddedEntry.init called with null arguments");
            return;
        }
        try {
            HiddenApiBypass.addHiddenApiExemptions("");
        } catch (Throwable t) {
            Log.w(TAG, "HiddenApiBypass exemption failed; continuing", t);
        }

        if (!EmbeddedNativeBridge.isLoaded()) {
            Log.e(TAG, "Native library libtelevipnext.so is not loaded; aborting hook init");
            return;
        }
        if (!EmbeddedNativeBridge.nativeInit()) {
            Log.e(TAG, "LSPlant nativeInit returned false; aborting hook init");
            return;
        }

        XposedCompat.setBackend(new EmbeddedLsplantBackend());
        Utils.modulePath = null;

        if (origPackageName != null && !origPackageName.isEmpty()
                && !origPackageName.equals(appInfo.packageName)) {
            try {
                PackageRenameHook.install(hostClassLoader, origPackageName, appInfo.packageName);
            } catch (Throwable t) {
                Log.w(TAG, "PackageRenameHook install failed; continuing", t);
            }
        }

        if (origCertBase64 != null && !origCertBase64.isEmpty()) {
            try {
                SignatureSpoofHook.install(appInfo.packageName, origCertBase64);
            } catch (Throwable t) {
                Log.w(TAG, "SignatureSpoofHook install failed; continuing", t);
            }
        }

        HookEntry.onPackageLoaded(appInfo.packageName, hostClassLoader, appInfo);
        Log.i(TAG, "TeleVip Next embedded LSPlant initialized for " + appInfo.packageName);
    }
}
