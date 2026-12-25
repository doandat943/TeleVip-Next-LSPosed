package com.magiii.televipnext.features.messages.menu;

/** Require a quiet layout before correction and a longer quiet period before success. */
final class CheckpointJumpSettle {
    static final long ADJUST_MS = 32L;
    static final long VERIFY_MS = 240L;
    private long since = -1L;
    private float anchor;
    private int top, bottom;
    private boolean line, finished;

    void reset() { since = -1L; }

    long observe(long now, float y, int viewportTop, int viewportBottom,
                 boolean hasLine, boolean atTarget, boolean busy) {
        if (busy || !Float.isFinite(y) || viewportBottom <= viewportTop) {
            reset();
            return 0L;
        }
        if (since < 0L || Math.abs(y - anchor) > 1f
                || top != viewportTop || bottom != viewportBottom
                || line != hasLine || finished != atTarget) {
            since = now;
            anchor = y;
            top = viewportTop;
            bottom = viewportBottom;
            line = hasLine;
            finished = atTarget;
        }
        return now - since;
    }
}
