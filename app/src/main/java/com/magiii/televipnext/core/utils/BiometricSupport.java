package com.magiii.televipnext.core.utils;

import android.content.Context;
import android.hardware.biometrics.BiometricManager;
import android.hardware.fingerprint.FingerprintManager;
import android.os.Build;

/**
 * Checks whether the current device supports biometric authentication with enrolled credentials.
 */
public final class BiometricSupport {

    private BiometricSupport() {}

    public static boolean isAvailable(Context ctx) {
        if (ctx == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return false;
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                BiometricManager bm = ctx.getSystemService(BiometricManager.class);
                int result = bm != null
                        ? bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK)
                        : BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE;
                return evaluateAvailability(Build.VERSION.SDK_INT, result, false, false);
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                BiometricManager bm = ctx.getSystemService(BiometricManager.class);
                @SuppressWarnings("deprecation")
                int result = bm != null
                        ? bm.canAuthenticate()
                        : BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE;
                return evaluateAvailability(Build.VERSION.SDK_INT, result, false, false);
            }
            @SuppressWarnings("deprecation")
            FingerprintManager fm = ctx.getSystemService(FingerprintManager.class);
            @SuppressWarnings("deprecation")
            boolean hw = fm != null && fm.isHardwareDetected();
            @SuppressWarnings("deprecation")
            boolean enrolled = fm != null && fm.hasEnrolledFingerprints();
            return evaluateAvailability(Build.VERSION.SDK_INT, -1, hw, enrolled);
        } catch (Throwable ignored) {
            return false;
        }
    }

    static boolean evaluateAvailability(
            int sdkInt, int biometricCanAuthResult, boolean fpHardware, boolean fpEnrolled) {
        if (sdkInt < Build.VERSION_CODES.P) {
            return false;
        }
        if (sdkInt >= Build.VERSION_CODES.Q) {
            return biometricCanAuthResult == BiometricManager.BIOMETRIC_SUCCESS;
        }
        return fpHardware && fpEnrolled;
    }
}
