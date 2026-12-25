package com.magiii.televipnext.features.messages.menu;

/** Coordinates are captured from the same list and divider geometry used for drawing. */
final class CheckpointJumpGeometry {
    private CheckpointJumpGeometry() {}
    static int scrollDelta(float dividerY, int visibleTop, int visibleBottom) {
        if (!Float.isFinite(dividerY) || visibleBottom <= visibleTop) return 0;
        return Math.round(dividerY - (visibleTop + (visibleBottom - visibleTop) / 2f));
    }
}
