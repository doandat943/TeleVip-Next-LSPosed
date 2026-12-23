package com.magiii.televipnext.embedded;

import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.os.Build;
import android.util.Base64;
import android.util.Log;

import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.function.Supplier;

/**
 * Spoofs the original APK signing certificate for the patched host package so checks relying
 * on {@link PackageManager#getPackageInfo} still observe the official signature, while
 * {@link #runWithoutSpoof} lets {@code UpdateManager} verify real standalone APK signers.
 */
public final class SignatureSpoofHook {

    private static final String TAG = "TeleVipNext";
    private static final ThreadLocal<Boolean> BYPASS = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private static volatile boolean installed = false;

    private SignatureSpoofHook() {}

    static boolean isBypassed() {
        return Boolean.TRUE.equals(BYPASS.get());
    }

    public static <T> T runWithoutSpoof(Supplier<T> action) {
        Boolean prev = BYPASS.get();
        BYPASS.set(Boolean.TRUE);
        try {
            return action.get();
        } finally {
            BYPASS.set(prev != null ? prev : Boolean.FALSE);
        }
    }

    public static void install(String targetPackage, String origCertBase64) {
        if (installed || targetPackage == null || targetPackage.isEmpty()
                || origCertBase64 == null || origCertBase64.isEmpty()) {
            return;
        }
        final byte[] certBytes = Base64.decode(origCertBase64, Base64.DEFAULT);
        if (certBytes == null || certBytes.length == 0) {
            return;
        }
        final Signature spoofSig = new Signature(certBytes);
        final BaseMethodHook hook = new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                if (Boolean.TRUE.equals(BYPASS.get())) return;
                if (param.args == null || param.args.length == 0) return;
                if (!(param.args[0] instanceof String pkg) || !targetPackage.equals(pkg)) return;
                Object result = param.getResult();
                if (!(result instanceof PackageInfo info)) return;
                applySpoof(info, spoofSig);
            }
        };

        try {
            Class<?> apmClass = Class.forName("android.app.ApplicationPackageManager");
            int hooked = 0;
            try {
                Method mInt = apmClass.getDeclaredMethod("getPackageInfo", String.class, int.class);
                HMethod.hookMethod(mInt, hook);
                hooked++;
            } catch (NoSuchMethodException ignored) {}

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                try {
                    Method mFlags = apmClass.getDeclaredMethod(
                            "getPackageInfo", String.class, PackageManager.PackageInfoFlags.class);
                    HMethod.hookMethod(mFlags, hook);
                    hooked++;
                } catch (NoSuchMethodException ignored) {}
            }

            if (hooked > 0) {
                installed = true;
                Log.i(TAG, "SignatureSpoofHook installed (" + hooked + " overloads) for " + targetPackage);
            }
        } catch (Throwable t) {
            Log.w(TAG, "Failed to install SignatureSpoofHook", t);
        }
    }

    @SuppressWarnings("deprecation")
    private static void applySpoof(PackageInfo info, Signature spoofSig) {
        if (info.signatures != null && info.signatures.length > 0) {
            info.signatures = new Signature[]{spoofSig};
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && info.signingInfo != null) {
            patchSigningInfo(info.signingInfo, spoofSig);
        }
    }

    private static void patchSigningInfo(SigningInfo signingInfo, Signature spoofSig) {
        try {
            Field detailsField = SigningInfo.class.getDeclaredField("mSigningDetails");
            detailsField.setAccessible(true);
            Object details = detailsField.get(signingInfo);
            if (details == null) return;
            Field sigsField = findFieldRecursive(details.getClass(), "mSignatures");
            if (sigsField == null) {
                sigsField = findFieldRecursive(details.getClass(), "signatures");
            }
            if (sigsField != null && sigsField.getType() == Signature[].class) {
                sigsField.setAccessible(true);
                sigsField.set(details, new Signature[]{spoofSig});
            }
            Field pastField = findFieldRecursive(details.getClass(), "mPastSigningCertificates");
            if (pastField == null) {
                pastField = findFieldRecursive(details.getClass(), "pastSigningCertificates");
            }
            if (pastField != null && pastField.getType() == Signature[].class) {
                pastField.setAccessible(true);
                pastField.set(details, new Signature[]{spoofSig});
            }
        } catch (Throwable t) {
            Log.w(TAG, "SigningInfo reflection patch skipped on this OS build", t);
        }
    }

    private static Field findFieldRecursive(Class<?> cls, String name) {
        for (Class<?> cur = cls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            try {
                return cur.getDeclaredField(name);
            } catch (NoSuchFieldException ignored) {}
        }
        return null;
    }
}
