package com.magiii.televipnext.features.vault;

import android.content.Context;

/**
 * In-memory unlock session tracker for optional Vault Lock, enforcing immediate or timed auto-lock
 * after the Vault sheet closes.
 */
public final class VaultLockSession {

    private static final Object LOCK = new Object();
    private static volatile boolean unlocked = false;
    private static volatile long lastClosedAtMs = 0L;
    private static volatile long unlockedAtMs = 0L;
    private static final long PENDING_UNLOCK_WINDOW_MS = 60_000L;
    private static volatile int activeVaultUiCount = 0;

    private VaultLockSession() {}

    public static boolean isUnlocked(VaultLockConfig.State st, long nowMs) {
        if (st == null || !st.enabled || !st.hasPinConfigured()) {
            return true;
        }
        synchronized (LOCK) {
            if (!unlocked) return false;
            if (activeVaultUiCount > 0) return true;
            if (lastClosedAtMs <= 0L) {
                // Unlocked but the sheet never opened (creation failed or the
                // caller went away): only honour it for a short window.
                long windowMs = Math.max(PENDING_UNLOCK_WINDOW_MS, st.autoLockSeconds * 1000L);
                if (unlockedAtMs > 0L && (nowMs - unlockedAtMs) > windowMs) {
                    unlocked = false;
                    unlockedAtMs = 0L;
                    return false;
                }
                return true;
            }
            if (st.autoLockSeconds <= 0) {
                unlocked = false;
                return false;
            }
            long graceMs = st.autoLockSeconds * 1000L;
            if ((nowMs - lastClosedAtMs) <= graceMs) {
                return true;
            }
            unlocked = false;
            return false;
        }
    }

    public static void markUnlocked() {
        markUnlocked(System.currentTimeMillis());
    }

    static void markUnlocked(long nowMs) {
        synchronized (LOCK) {
            unlocked = true;
            unlockedAtMs = Math.max(1L, nowMs);
            if (activeVaultUiCount == 0) {
                lastClosedAtMs = 0L;
            }
        }
    }

    public static void onVaultOpened() {
        synchronized (LOCK) {
            activeVaultUiCount++;
            lastClosedAtMs = 0L;
        }
    }

    public static void onVaultClosed(Context ctx, long nowMs) {
        VaultLockConfig.State st = VaultLockConfig.load(ctx);
        onVaultClosed(nowMs, st.autoLockSeconds);
    }

    public static void onVaultClosed(long nowMs, int autoLockSeconds) {
        synchronized (LOCK) {
            if (activeVaultUiCount == 0) {
                // Stray close (sheet creation failed before onVaultOpened, or a
                // double dismiss): do not refresh the grace clock or lock a
                // session another sheet may still be using.
                return;
            }
            activeVaultUiCount--;
            if (activeVaultUiCount == 0) {
                lastClosedAtMs = Math.max(1L, nowMs);
                if (autoLockSeconds <= 0) {
                    unlocked = false;
                }
            }
        }
    }

    public static void lockNow() {
        synchronized (LOCK) {
            unlocked = false;
            lastClosedAtMs = 0L;
            unlockedAtMs = 0L;
            activeVaultUiCount = 0;
        }
    }

    public static void resetForTests() {
        lockNow();
    }
}
