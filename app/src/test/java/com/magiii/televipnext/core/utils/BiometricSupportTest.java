package com.magiii.televipnext.core.utils;

import android.hardware.biometrics.BiometricManager;
import android.os.Build;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class BiometricSupportTest {

    @Test
    public void evaluatesAvailabilityAcrossAndroidApiLevels() {
        assertFalse(BiometricSupport.evaluateAvailability(Build.VERSION_CODES.O_MR1, BiometricManager.BIOMETRIC_SUCCESS, true, true));

        assertFalse(BiometricSupport.evaluateAvailability(Build.VERSION_CODES.P, BiometricManager.BIOMETRIC_SUCCESS, false, false));
        assertFalse(BiometricSupport.evaluateAvailability(Build.VERSION_CODES.P, BiometricManager.BIOMETRIC_SUCCESS, true, false));
        assertFalse(BiometricSupport.evaluateAvailability(Build.VERSION_CODES.P, BiometricManager.BIOMETRIC_SUCCESS, false, true));
        assertTrue(BiometricSupport.evaluateAvailability(Build.VERSION_CODES.P, BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE, true, true));

        assertTrue(BiometricSupport.evaluateAvailability(Build.VERSION_CODES.Q, BiometricManager.BIOMETRIC_SUCCESS, false, false));
        assertFalse(BiometricSupport.evaluateAvailability(Build.VERSION_CODES.Q, BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED, true, true));

        assertTrue(BiometricSupport.evaluateAvailability(Build.VERSION_CODES.UPSIDE_DOWN_CAKE, BiometricManager.BIOMETRIC_SUCCESS, false, false));
        assertFalse(BiometricSupport.evaluateAvailability(Build.VERSION_CODES.UPSIDE_DOWN_CAKE, BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE, true, true));
    }
}
