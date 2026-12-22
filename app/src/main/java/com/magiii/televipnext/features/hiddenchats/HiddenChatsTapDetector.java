package com.magiii.televipnext.features.hiddenchats;

/**
 * Pure-Java gesture state machine for Hidden Chats title taps:
 * <ul>
 *     <li>While locked: detects a secret multi-tap sequence (2–7 taps within {@link #SECRET_TAP_GAP_MS}).</li>
 *     <li>While unlocked: detects a double-tap (within {@link #DOUBLE_TAP_GAP_MS}) to lock immediately.</li>
 * </ul>
 */
public final class HiddenChatsTapDetector {

    public static final long SECRET_TAP_GAP_MS = 650L;
    public static final long DOUBLE_TAP_GAP_MS = 350L;

    public enum Action {
        NONE,
        OPEN_VAULT_PIN,
        OPEN_VAULT_DIRECT,
        LOCK_NOW
    }

    private int secretTapCount = 0;
    private long lastSecretTapMs = -1L;
    private long lastHideTapMs = -1L;

    public synchronized Action onTap(long nowMs, boolean isUnlocked, HiddenChatsConfig.State cfg) {
        if (cfg == null || !cfg.enabled || !cfg.hasPinConfigured()) {
            reset();
            return Action.NONE;
        }

        if (isUnlocked) {
            clearSecretTapState();
            if (!cfg.hideOnTitleDoubleTap) {
                lastHideTapMs = -1L;
                return Action.NONE;
            }
            if (isWithinGap(nowMs, lastHideTapMs, DOUBLE_TAP_GAP_MS)) {
                reset();
                return Action.LOCK_NOW;
            }
            lastHideTapMs = nowMs;
            return Action.NONE;
        }

        lastHideTapMs = -1L;
        if (!cfg.triggerSecretTapEnabled) {
            clearSecretTapState();
            return Action.NONE;
        }

        int targetCount = Math.max(HiddenChatsConfig.MIN_SECRET_TAP_COUNT,
                Math.min(HiddenChatsConfig.MAX_SECRET_TAP_COUNT, cfg.triggerSecretTapCount));
        if (isWithinGap(nowMs, lastSecretTapMs, SECRET_TAP_GAP_MS)) {
            secretTapCount++;
        } else {
            secretTapCount = 1;
        }
        lastSecretTapMs = nowMs;

        if (secretTapCount >= targetCount) {
            reset();
            return cfg.triggerSecretTapMode == HiddenChatsConfig.SECRET_TAP_MODE_DIRECT
                    ? Action.OPEN_VAULT_DIRECT
                    : Action.OPEN_VAULT_PIN;
        }
        return Action.NONE;
    }

    public synchronized void reset() {
        clearSecretTapState();
        lastHideTapMs = -1L;
    }

    private void clearSecretTapState() {
        secretTapCount = 0;
        lastSecretTapMs = -1L;
    }

    private static boolean isWithinGap(long nowMs, long lastTapMs, long maxGapMs) {
        return lastTapMs >= 0L && nowMs >= lastTapMs && (nowMs - lastTapMs) <= maxGapMs;
    }
}
