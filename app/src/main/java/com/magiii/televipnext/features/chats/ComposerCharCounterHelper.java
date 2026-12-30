package com.magiii.televipnext.features.chats;

/**
 * Pure-Java state formatter for the live Composer Character Counter badge.
 */
public final class ComposerCharCounterHelper {

    public static final int TEXT_LIMIT = 4096;
    public static final int CAPTION_LIMIT_STANDARD = 1024;
    public static final int CAPTION_LIMIT_PREMIUM = 2048;

    public static final int SEVERITY_NORMAL = 0;
    public static final int SEVERITY_WARN = 1;
    public static final int SEVERITY_OVER = 2;

    public static final class BadgeState {
        public final boolean visible;
        public final String text;
        public final int severity;

        public BadgeState(boolean visible, String text, int severity) {
            this.visible = visible;
            this.text = text;
            this.severity = severity;
        }
    }

    private static final BadgeState HIDDEN = new BadgeState(false, "", SEVERITY_NORMAL);

    private ComposerCharCounterHelper() {}

    public static int resolveLimit(boolean isCaption, boolean isRealPremium) {
        if (!isCaption) return TEXT_LIMIT;
        return isRealPremium ? CAPTION_LIMIT_PREMIUM : CAPTION_LIMIT_STANDARD;
    }

    public static BadgeState format(CharSequence input, int limit) {
        int len = input != null ? input.length() : 0;
        if (len <= 0) return HIDDEN;
        int safeLimit = limit > 0 ? limit : TEXT_LIMIT;
        int warnThreshold = (int) Math.floor(safeLimit * 0.90);
        if (len > safeLimit) {
            return new BadgeState(true, len + "/" + safeLimit, SEVERITY_OVER);
        }
        if (len >= warnThreshold) {
            return new BadgeState(true, len + "/" + safeLimit, SEVERITY_WARN);
        }
        return new BadgeState(true, String.valueOf(len), SEVERITY_NORMAL);
    }
}
