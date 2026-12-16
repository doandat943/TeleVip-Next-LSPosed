package com.magiii.televipnext.design.tokens;

/**
 * WCAG 2.1 contrast &amp; color blending utilities used by {@link PaletteEngine} to guarantee
 * readable typography and interactive controls across Light, Dark, Material You, and Custom themes.
 * <p>
 * Pure integer ARGB math (no {@code android.graphics.Color} runtime dependency), so unit tests
 * execute identically on the host JVM and Android ART.
 */
public final class ContrastGuard {

    public static final double MIN_TEXT_CONTRAST = 4.5;
    public static final double MIN_LARGE_UI_CONTRAST = 3.0;

    private ContrastGuard() {}

    public static int argb(int a, int r, int g, int b) {
        return ((clamp8(a) & 0xFF) << 24)
                | ((clamp8(r) & 0xFF) << 16)
                | ((clamp8(g) & 0xFF) << 8)
                | (clamp8(b) & 0xFF);
    }

    public static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((clamp8(alpha) & 0xFF) << 24);
    }

    public static int alpha(int color) {
        return (color >>> 24) & 0xFF;
    }

    public static int red(int color) {
        return (color >>> 16) & 0xFF;
    }

    public static int green(int color) {
        return (color >>> 8) & 0xFF;
    }

    public static int blue(int color) {
        return color & 0xFF;
    }

    /** Linearly blends {@code c1} toward {@code c2} by {@code ratio} in {@code [0, 1]}. */
    public static int blend(int c1, int c2, float ratio) {
        float t = Math.max(0f, Math.min(1f, ratio));
        float inv = 1f - t;
        int a = Math.round(alpha(c1) * inv + alpha(c2) * t);
        int r = Math.round(red(c1) * inv + red(c2) * t);
        int g = Math.round(green(c1) * inv + green(c2) * t);
        int b = Math.round(blue(c1) * inv + blue(c2) * t);
        return argb(a, r, g, b);
    }

    /** Composites a translucent {@code fg} over an opaque {@code bg}. */
    public static int compositeOver(int fg, int bg) {
        int a = alpha(fg);
        if (a >= 255) return fg;
        if (a <= 0) return bg | 0xFF000000;
        float t = a / 255f;
        float inv = 1f - t;
        int r = Math.round(red(fg) * t + red(bg) * inv);
        int g = Math.round(green(fg) * t + green(bg) * inv);
        int b = Math.round(blue(fg) * t + blue(bg) * inv);
        return argb(255, r, g, b);
    }

    /** WCAG 2.1 relative luminance in {@code [0, 1]} (ignores alpha). */
    public static double relativeLuminance(int color) {
        double r = linearizeChannel(red(color) / 255.0);
        double g = linearizeChannel(green(color) / 255.0);
        double b = linearizeChannel(blue(color) / 255.0);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    /** WCAG 2.1 contrast ratio in {@code [1.0, 21.0]} after compositing {@code fg} over {@code bg}. */
    public static double contrastRatio(int fg, int bg) {
        int opaqueBg = bg | 0xFF000000;
        int effectiveFg = compositeOver(fg, opaqueBg);
        double l1 = relativeLuminance(effectiveFg);
        double l2 = relativeLuminance(opaqueBg);
        double lighter = Math.max(l1, l2);
        double darker = Math.min(l1, l2);
        return (lighter + 0.05) / (darker + 0.05);
    }

    /**
     * Adjusts {@code fg} toward near-black or near-white if needed so its contrast against
     * {@code bg} meets at least {@code minRatio}, while preserving its hue as closely as possible.
     */
    public static int ensureContrast(int fg, int bg, double minRatio) {
        int opaqueBg = bg | 0xFF000000;
        int fgAlpha = alpha(fg);
        int opaqueFg = fg | 0xFF000000;
        if (contrastRatio(opaqueFg, opaqueBg) >= minRatio) {
            return fg;
        }

        double bgLum = relativeLuminance(opaqueBg);
        int target = bgLum > 0.45 ? 0xFF0B111C : 0xFFF8FAFF;
        if (contrastRatio(target, opaqueBg) < minRatio) {
            target = bgLum > 0.45 ? 0xFF000000 : 0xFFFFFFFF;
        }

        float lo = 0f;
        float hi = 1f;
        int best = target;
        for (int i = 0; i < 12; i++) {
            float mid = (lo + hi) * 0.5f;
            int candidate = blend(opaqueFg, target, mid);
            if (contrastRatio(candidate, opaqueBg) >= minRatio) {
                best = candidate;
                hi = mid;
            } else {
                lo = mid;
            }
        }
        return withAlpha(best, fgAlpha == 0 ? 255 : fgAlpha);
    }

    /**
     * Returns pure white or dark ink for foreground text/icons over {@code surfaceColor}.
     * Prefers crisp white on saturated mid-dark accents (such as iOS/Telegram blue) whenever
     * contrast meets bold UI legibility ({@code >= 3.5:1}), reserving dark ink for bright/pastel fills.
     */
    public static int bestOnColor(int surfaceColor) {
        double whiteRatio = contrastRatio(0xFFFFFFFF, surfaceColor);
        if (whiteRatio >= 3.5) {
            return 0xFFFFFFFF;
        }
        double inkRatio = contrastRatio(0xFF0F172A, surfaceColor);
        return whiteRatio >= inkRatio ? 0xFFFFFFFF : 0xFF0F172A;
    }

    /** Parses {@code #RRGGBB} or {@code #AARRGGBB} hex strings safely; returns {@code fallback} if invalid. */
    public static int parseHexColor(String hex, int fallback) {
        if (hex == null) return fallback;
        String s = hex.trim();
        if (s.startsWith("#")) s = s.substring(1);
        if (s.length() == 6) {
            try {
                return (int) (0xFF000000L | Long.parseLong(s, 16));
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        if (s.length() == 8) {
            try {
                return (int) Long.parseLong(s, 16);
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    /** Formats an ARGB integer as uppercase {@code #RRGGBB}. */
    public static String toRgbHex(int color) {
        return String.format("#%06X", color & 0x00FFFFFF);
    }

    private static double linearizeChannel(double c) {
        return c <= 0.03928 ? (c / 12.92) : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    private static int clamp8(int v) {
        return v < 0 ? 0 : Math.min(255, v);
    }
}
